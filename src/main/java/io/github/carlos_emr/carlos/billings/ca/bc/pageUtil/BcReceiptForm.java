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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingUpdateBilling2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Recipient;

/**
 * What the receipt of a bill in British Columbia sends to be stored.
 *
 * @param billingNo        the invoice to which the note belongs
 * @param receiptBillingNo all invoices of the receipt
 * @since 2026-12-29
 */
public record BcReceiptForm(Integer billingNo, List<Integer> receiptBillingNo, String recipientName,
                            String recipientAddress, String recipientCity, String recipientProvince,
                            String recipientPostal, String messageNotes) {

    /** The longest postal code that the database holds. It would cut a longer one without an error. */
    private static final int POSTAL_LENGTH = 6;

    public BcReceiptForm {
        receiptBillingNo = receiptBillingNo == null ? List.of() : receiptBillingNo;
    }

    /** The page sends all fields, also the empty ones. A missing one would blank what is stored. */
    boolean isComplete() {
        Stream<Object> fields = Stream.of(billingNo, recipientName, recipientAddress, recipientCity, recipientProvince,
                recipientPostal, messageNotes);
        return Stream.concat(fields, receiptBillingNo.stream()).noneMatch(Objects::isNull);
    }

    /** An invoice would be mailed to half a postal code. */
    boolean hasPostalCodeThatIsTooLong() {
        return recipient().postal().length() > POSTAL_LENGTH;
    }

    /** The postal code is stored without its blanks. */
    Recipient recipient() {
        return new Recipient(recipientName, recipientAddress, recipientCity, recipientProvince,
                recipientPostal.replaceAll("\\s", ""));
    }
}
