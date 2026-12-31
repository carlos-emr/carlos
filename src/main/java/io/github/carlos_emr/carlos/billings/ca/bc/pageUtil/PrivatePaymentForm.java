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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from ReceivePayment2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.regex.Pattern;

/**
 * The fields of "Receive Payment".
 *
 * @param billingmasterNo the line of the bill
 * @param isRefund        {@code true} takes the amount from what was paid
 */
record PrivatePaymentForm(String billNo, String billingmasterNo, String amountReceived, String paymentMethod,
                          String isRefund) {

    private static final Pattern NUMBER = Pattern.compile("\\d{1,9}");
    private static final Pattern AMOUNT = Pattern.compile("\\d{1,4}(\\.\\d{1,2})?");
    /** What the column of the history holds, with the minus sign of a refund. */
    private static final int AMOUNT_WIDTH = 7;

    boolean isComplete() {
        return matches(NUMBER, billingmasterNo) && matches(NUMBER, billNo) && matches(NUMBER, paymentMethod)
                && matches(AMOUNT, amountReceived);
    }

    /** What the payment adds to the history. Only a complete form has an amount. */
    double amount() {
        double entered = Double.parseDouble(amountReceived);
        return "true".equals(isRefund) ? -entered : entered;
    }

    boolean isAmountWithinLimits() {
        return amount() != 0 && String.valueOf(amount()).length() <= AMOUNT_WIDTH;
    }

    private static boolean matches(Pattern pattern, String value) {
        return value != null && pattern.matcher(value).matches();
    }
}
