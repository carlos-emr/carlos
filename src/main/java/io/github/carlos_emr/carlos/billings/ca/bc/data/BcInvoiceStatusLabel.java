/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import io.github.carlos_emr.carlos.billing.CA.BC.model.BcBillingConstants;
import io.github.carlos_emr.carlos.commn.model.Billing;

/** The words that describe a BC invoice's status on the billing report. */
public final class BcInvoiceStatusLabel {

    private static final String PREFIX = "billing.bc.report.status.";

    private BcInvoiceStatusLabel() {
    }

    /**
     * @param invoice the invoice to describe
     * @return the message key for its status, or null when the status is none that CARLOS writes
     */
    public static String messageKey(Billing invoice) {
        String status = invoice.getStatus();
        if (status == null) {
            return null;
        }
        return switch (status) {
            case BcBillingConstants.NOTSUBMITTED -> PREFIX + insurer(invoice.getBillingtype());
            case BcBillingConstants.WCB -> PREFIX + "billWcb";
            case BcBillingConstants.BILLPATIENT -> PREFIX + "billPatient";
            case BcBillingConstants.PAIDPRIVATE -> PREFIX + "paidPrivate";
            case BcBillingConstants.DONOTBILL -> PREFIX + "doNotBill";
            case BcBillingConstants.CAPITATED -> PREFIX + "capitated";
            case BcBillingConstants.REJECTED -> PREFIX + "rejected";
            case BcBillingConstants.REFUSED -> PREFIX + "refused";
            case BcBillingConstants.HELD -> PREFIX + "held";
            case BcBillingConstants.DATACENTERCHANGED -> PREFIX + "dataCentreChanged";
            case BcBillingConstants.PAIDWITHEXP -> PREFIX + "paidWithExplanation";
            case BcBillingConstants.BADDEBT -> PREFIX + "badDebt";
            case BcBillingConstants.COLLECTION -> PREFIX + "collection";
            default -> null;
        };
    }

    /** A new WCB or ICBC invoice has the same status as an MSP one; only its billing type names the insurer. */
    private static String insurer(String billingType) {
        if (billingType == null) {
            return "billMsp";
        }
        return switch (billingType) {
            case BcBillingConstants.BILLTYPE_WCB -> "billWcb";
            case BcBillingConstants.BILLTYPE_ICBC -> "billIcbc";
            case BcBillingConstants.BILLTYPE_PRI -> "billPatient";
            default -> "billMsp";
        };
    }
}
