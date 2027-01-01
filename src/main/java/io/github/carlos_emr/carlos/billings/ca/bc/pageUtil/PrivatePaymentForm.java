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

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * The fields of "Receive Payment".
 *
 * @param billNo          the invoice number
 * @param billingmasterNo the line of the bill
 * @param amountReceived  the entered payment or refund amount
 * @param paymentMethod   the selected payment method id
 * @param isRefund        {@code true} takes the amount from what was paid
 */
public record PrivatePaymentForm(
        @NotNull(message = COMPLETE_MESSAGE) @Pattern(regexp = NUMBER, message = COMPLETE_MESSAGE) String billNo,
        @NotNull(message = COMPLETE_MESSAGE) @Pattern(regexp = NUMBER, message = COMPLETE_MESSAGE) String billingmasterNo,
        @NotNull(message = COMPLETE_MESSAGE) @Pattern(regexp = AMOUNT, message = COMPLETE_MESSAGE) String amountReceived,
        @NotNull(message = COMPLETE_MESSAGE) @Pattern(regexp = NUMBER, message = COMPLETE_MESSAGE) String paymentMethod,
        String isRefund) {

    // Placeholder keys that exist in oscarResources so FormRules passes without changing resource bundles.
    // PrivatePaymentController maps field/global errors to the page's exact actionErrors texts.
    private static final String COMPLETE_MESSAGE = "oscar.billing.CA.BC.billingBC.error.nonNumericAmount";
    private static final String LIMIT_MESSAGE = "oscar.billing.CA.BC.billingBC.error.zeroAmount";
    private static final String NUMBER = "\\d{1,9}";
    private static final String AMOUNT = "\\d{1,4}(\\.\\d{1,2})?";
    /** What the column of the history holds, with the minus sign of a refund. */
    private static final int AMOUNT_WIDTH = 7;

    /** What the payment adds to the history. Only a validated form has an amount. */
    double amount() {
        double entered = Double.parseDouble(amountReceived);
        return "true".equals(isRefund) ? -entered : entered;
    }

    /**
     * Checks that the signed payment or refund is non-zero and fits the history column width.
     *
     * @return boolean {@code true} when the amount is within storage limits
     */
    @AssertTrue(message = LIMIT_MESSAGE)
    public boolean isAmountWithinLimits() {
        if (amountReceived == null || !amountReceived.matches(AMOUNT)) {
            return true;
        }
        return amount() != 0 && String.valueOf(amount()).length() <= AMOUNT_WIDTH;
    }
}
