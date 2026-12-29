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

import java.util.Objects;

import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

/**
 * A bill correction that {@link BillingCorrectionService} refused for a reason the user can act
 * on. {@code UpdateBillingOnCorrectionController} answers it with HTTP 409 and
 * {@code billingCorrectionRefused.jsp}, which shows the reason's bundle message; every other
 * {@link BillingValidationException} still reaches the {@code billing-on} global exception
 * mapping.
 *
 * <p>Thrown from inside the service's transaction, so nothing the correction changed is saved.
 * The argument is a row number, a service code or {@code null}, never a patient value: it is shown on the
 * page.</p>
 *
 * @since 2026-12-10
 */
public class BillingCorrectionRefusedException extends BillingValidationException {

    private static final long serialVersionUID = 1L;

    /** Why the correction was refused; each reason names the bundle message the page shows. */
    public enum Reason {
        /** The bill changed after the correction page was opened. */
        STALE("billing.billingCorrection.refused.stale"),
        /**
         * A line cannot be priced: its amount was left blank and its code has no current fee in
         * the schedule for the service date (unknown, or ended), or its amount is not a number.
         */
        ITEM_FEE_UNAVAILABLE("billing.billingCorrection.refused.itemFeeUnavailable"),
        /** The submitted row is incomplete or its original tuple matches no active line. */
        INCOMPLETE_ROW("billing.billingCorrection.refused.incompleteRow"),
        /** The submitted quantity is invalid for the destination payment program. */
        INVALID_UNITS("billing.billingCorrection.refused.invalidUnits"),
        /** Ministry claims cannot contain a negative line amount. */
        NEGATIVE_MINISTRY_FEE("billing.billingCorrection.refused.negativeMinistryFee"),
        /** The submitted form contains duplicate controls or a slot outside the rendered range. */
        UNSUPPORTED_ROWS("billing.billingCorrection.refused.unsupportedRows"),
        /** Settling would leave the payments recorded on the bill above its total. */
        PAID_EXCEEDS_TOTAL("billing.billingCorrection.refused.paidExceedsTotal");

        private final String messageKey;

        Reason(String messageKey) {
            this.messageKey = messageKey;
        }

        /** @return the {@code oscarResources} key of the message the refusal page shows */
        public String messageKey() {
            return messageKey;
        }
    }

    private final Reason reason;
    private final String argument;

    /**
     * @param reason   why the correction was refused
     * @param argument the message's {@code {0}} value, a row number, a service code, or {@code null}
     */
    public BillingCorrectionRefusedException(Reason reason, String argument) {
        super("Bill correction refused: " + Objects.requireNonNull(reason, "reason").name());
        this.reason = reason;
        this.argument = argument;
    }

    /** @return why the correction was refused */
    public Reason reason() {
        return reason;
    }

    /** @return the message's {@code {0}} value (a row number or service code), or {@code null} */
    public String argument() {
        return argument;
    }

    /** @return the {@code oscarResources} key of the message the refusal page shows */
    public String messageKey() {
        return reason.messageKey();
    }
}
