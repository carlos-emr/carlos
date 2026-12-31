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
 */
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingViewBean.java and BillingBillingManager.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * A stored bill in British Columbia as the pages show it: the bill itself, and the receipt that the patient gets.
 *
 * <p>A receipt can combine several invoices, because a private bill is stored as one invoice for each service. The
 * lines come from all of them, everything else from the first one.</p>
 *
 * @param claim        the last claim line of the invoice; the visit, the diagnoses and the referrals are the same on all
 * @param healthNumber as the claim to MSP names the patient
 * @param note         what the clinic noted for itself
 * @param noteToMsp    what goes to MSP with the claim
 * @param payee        whom the patient pays, as the billing provider wants it on a receipt; empty for nobody
 * @param numbers      the invoices that were asked for, in this order
 * @since 2026-12-31
 */
public record BcBillViewModel(Billing invoice, Billingmaster claim, Demographic patient, String healthNumber,
                              Names names, List<Line> lines, Recipient recipient, String note, String noteToMsp,
                              String payee, List<Integer> numbers) {

    /** The texts for the numbers and codes of the bill; empty for one that nobody knows any more. */
    public record Names(String practitioner, String billingProvider, String creator, List<Diagnosis> diagnoses) {
    }

    /** One of the three diagnoses of a claim. */
    public record Diagnosis(String code, String description) {
    }

    /** Who gets the bill: the patient, or whom somebody entered on the receipt. */
    public record Recipient(String name, String address, String city, String province, String postal) {
    }

    /**
     * A service of the bill with the amount for which it was billed, whatever the fee list says by now.
     *
     * @param claim   the number of the claim line, for which payments are recorded
     * @param invoice the invoice of this line, which is not always the first one of a receipt
     */
    public record Line(int claim, int invoice, String serviceCode, String description, double units, double amount) {

        /** What one unit cost. Older and imported claims can have an amount but no quantity. */
        public double price() {
            return units == 0 ? 0 : amount / units;
        }

        public String shownPrice() {
            return BcBillAmounts.cents(price());
        }

        public String shownAmount() {
            return BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP).toString();
        }
    }

    public String serviceDate() {
        return ConversionUtils.toDateString(invoice.getBillingDate());
    }

    public String admissionDate() {
        return ConversionUtils.toDateString(invoice.getVisitDate());
    }

    /** A stored claim does not keep the tax apart from its amount, so this is the subtotal as well. */
    public double total() {
        return lines.stream().mapToDouble(Line::amount).reduce(0, Double::sum);
    }

    public String shownTotal() {
        return BcBillAmounts.cents(total());
    }
}
