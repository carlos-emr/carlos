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
package io.github.carlos_emr.carlos.billings.ca.on.validator;

import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import java.math.BigDecimal;
import java.util.List;

/**
 * Refuses a payment write to an invoice whose payment history is not in CARLOS's shape.
 *
 * <p>CARLOS records each payment or refund as a {@code billing_on_payment} row carrying the
 * amount, and keeps one {@code billing_on_ext} row per invoice for each running account key
 * ({@code payment}, {@code refund}, {@code payDate}, ...). OSCAR 19's correction page instead
 * recorded a zero-total payment row with the amount on linked {@code billing_on_ext} rows, one
 * set per payment. On such an invoice the settle and reversal arithmetic counts those payments
 * as nothing (the invoice would be collected twice), and the single-row account reads fail.</p>
 *
 * <p>The OSCAR 19 import converts these invoices; it leaves alone, and reports privately, any
 * invoice whose payments do not add up to the paid amount on its header. This check keeps
 * such an invoice from being changed further until the clinic has corrected it: it is called
 * after the invoice row is locked and before anything is written.</p>
 *
 * @since 2026-12-09
 */
public final class BillingPaymentHistoryValidator {

    private BillingPaymentHistoryValidator() {
    }

    /**
     * Throws when the invoice holds unconverted OSCAR 19 payment history.
     *
     * @param extDao    the invoice extension DAO
     * @param billingNo the invoice, already locked by the caller
     * @throws BillingValidationException when the invoice holds an account key in more than one
     *         row, or a zero-total payment row with a non-zero linked payment or refund amount;
     *         the caller's transaction must roll back
     */
    public static void requireCarlosPaymentHistory(BillingONExtDao extDao, int billingNo) {
        List<String> repeated = extDao.findAccountKeysHeldMoreThanOnce(billingNo);
        boolean uncounted = holdsUncountedPayments(extDao, billingNo);
        if (!repeated.isEmpty() || uncounted) {
            // Keys and the invoice number only: no amounts, no patient.
            MiscUtils.getLogger().warn("Invoice {} holds unconverted OSCAR 19 payment history"
                    + " (repeated account keys {}, uncounted linked amounts {}); payment write refused",
                    billingNo, repeated, uncounted);
            throw new BillingValidationException("Invoice " + billingNo
                    + " still holds payments recorded by OSCAR 19 that were not converted when the"
                    + " clinic's records were imported, so its paid amount cannot be trusted."
                    + " Payments, refunds and settlement cannot be recorded on it until it has been"
                    + " corrected. Ask your CARLOS administrator about the OSCAR 19 import's billing"
                    + " payment report.");
        }
    }

    /**
     * Whether the invoice holds unconverted OSCAR 19 payment history, for pages that show a
     * balance: such an invoice's paid amount and account rows cannot be trusted.
     *
     * @param extDao    the invoice extension DAO
     * @param billingNo the invoice
     * @return {@code true} when {@link #requireCarlosPaymentHistory} would refuse a write
     */
    public static boolean holdsUnconvertedPaymentHistory(BillingONExtDao extDao, int billingNo) {
        return !extDao.findAccountKeysHeldMoreThanOnce(billingNo).isEmpty()
                || holdsUncountedPayments(extDao, billingNo);
    }

    private static boolean holdsUncountedPayments(BillingONExtDao extDao, int billingNo) {
        return extDao.findAmountsOnZeroTotalPayments(billingNo).stream()
                .anyMatch(BillingPaymentHistoryValidator::nonZero);
    }

    /** A stored amount other than zero; a value that is not a number counts, since it cannot be summed. */
    private static boolean nonZero(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        try {
            return new BigDecimal(raw.trim()).signum() != 0;
        } catch (NumberFormatException notANumber) {
            return true;
        }
    }
}
