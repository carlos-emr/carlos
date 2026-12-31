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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingReProcessBillController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import org.springframework.http.HttpStatus;

/**
 * A bill was not saved, and nothing else of the same save was: the exception ends its transaction.
 *
 * @since 2003-03-14
 */
public final class BillNotSavedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Why, with the text for the user and the one for the log of the server. */
    public enum Reason {
        STALE(HttpStatus.CONFLICT, "billing.billingCorrection.refused.stale", "The bill changed since it was opened"),
        NO_SUCH_BILL(HttpStatus.NOT_FOUND, "billing.billingCorrection.refused.noBill", "There is no such bill"),
        VALUES(HttpStatus.BAD_REQUEST, "billing.billingCorrection.refused.values", "A number, amount or date of the bill is not one"),
        SERVICE_DATE(HttpStatus.BAD_REQUEST, "billing.billingCorrection.alert.validServiceDate",
                "Enter the billing date as year, month and day."),
        HEALTH_NUMBER(HttpStatus.BAD_REQUEST, "error.refusal.healthNumberMissing",
                "The chart names another insurer but has no health number."),
        INSTITUTIONAL_NUMBER(HttpStatus.BAD_REQUEST, "billing.billingCorrection.alert.institutionalNumber",
                "An institutional claim needs a registration number."),
        WORK_SAFE_FORM(HttpStatus.BAD_REQUEST, "billing.billingCorrection.alert.wcbForm",
                "The WorkSafeBC claim needs one form of the same patient with the same service code."),
        WORK_SAFE_NUMBER(HttpStatus.BAD_REQUEST, "billing.billingCorrection.alert.wcbHealthNumber",
                "The WorkSafeBC claim needs a valid BC health number in the chart and dependent number 00."),
        PHYSICIAN(HttpStatus.BAD_REQUEST, "billing.billingCorrection.refused.physician",
                "The physician has no billing number or no practitioner number.");

        private final HttpStatus status;
        private final String text;
        private final String forTheLog;

        Reason(HttpStatus status, String text, String forTheLog) {
            this.status = status;
            this.text = text;
            this.forTheLog = forTheLog;
        }

        HttpStatus status() {
            return status;
        }

        /** The key of the text that the user gets. */
        String text() {
            return text;
        }

        String forTheLog() {
            return forTheLog;
        }
    }

    private final Reason reason;
    private final int invoice;

    /** @param invoice the invoice that stopped the save; Bill Status names it */
    BillNotSavedException(Reason reason, int invoice) {
        super(reason.forTheLog());
        this.reason = reason;
        this.invoice = invoice;
    }

    public Reason reason() {
        return reason;
    }

    public int invoice() {
        return invoice;
    }
}
