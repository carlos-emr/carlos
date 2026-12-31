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
 * Original author: Dennis Warren, Company Colcamex Resources, Jun 4, 2012; revised Jun 6, 2012
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from QuickBillingBCHandler.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * One line for the list of quick billing.
 *
 * @param provider      the billing physician; like the next two only sent until the first bill is on the list
 * @param visitLocation the service location
 * @param visitDate     the day of the visit as {@code dd-mm-yyyy}
 * @param ptName        the name as it was typed, to show it again
 * @param ptNumber      the patient whom the search for the name found
 * @param halfBilling   how often the service was done, less than three times; empty for once
 * @since 2026-12-31
 */
public record QuickBillForm(String provider, String visitLocation, String visitDate, String ptName, Integer ptNumber,
        @NotBlank String billingCode,
        @Pattern(regexp = "|[12](\\.\\d?)?|0?\\.(\\d?[1-9]|[1-9]0)") String halfBilling,
        @NotBlank String dxCode1) {

    /** @return how often the service was done */
    public String units() {
        return halfBilling == null || halfBilling.isEmpty() ? "1" : halfBilling;
    }
}
