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

import java.util.regex.Pattern;

import io.github.carlos_emr.Misc;

/**
 * The claim that a debit request takes back: its sequence number and the day on which MSP received it. The original
 * claim number of a claim is the number of the data centre (5), the sequence number (7) and the day (8).
 *
 * @since 2003-03-14
 */
public record DebitReference(String sequence, String day) {

    /** The submission code of a debit request. */
    private static final String DEBIT = "E";
    private static final Pattern DAY = Pattern.compile("\\d{1,8}");

    /** Reads an original claim number. What a short one does not have is empty. */
    static DebitReference of(String originalClaim) {
        String number = originalClaim == null ? "" : originalClaim;
        return new DebitReference(number.length() < 12 ? "" : number.substring(5, 12),
                number.length() < 20 ? "" : number.substring(12, 20));
    }

    static boolean isNeededFor(String submissionCode) {
        return DEBIT.equals(submissionCode);
    }

    boolean hasDay() {
        return day != null && DAY.matcher(day.trim()).matches();
    }

    /** The original claim number to store; zeros for a claim that takes nothing back. */
    String numberFor(String submissionCode, String dataCentre) {
        return isNeededFor(submissionCode)
                ? Misc.forwardZero(dataCentre, 5) + Misc.forwardZero(sequence, 7) + Misc.forwardZero(day.trim(), 8)
                : Misc.forwardZero("", 20);
    }
}
