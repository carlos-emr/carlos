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

import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;

/**
 * What a button of Adjust Bill or Bill Status does with a claim.
 *
 * @since 2003-03-14
 */
public enum BillOperation {

    SAVE, RESUBMIT, SETTLE, REVERT_TO_PAID_WITH_EXPLANATION;

    /**
     * The statuses to store.
     *
     * @param claim       the claim; empty if it keeps its status
     * @param invoice     the invoice; {@code null} if it keeps its status
     * @param choosesMsp  whether the user picked "Bill MSP", which makes another insurer's claim one of MSP
     */
    record StatusChange(String claim, String invoice, boolean choosesMsp) { }

    /** @param picked the type of bill that the user picked on Adjust Bill, or an empty text */
    StatusChange changeFor(String picked) {
        boolean choosesMsp = MSPReconcile.NOTSUBMITTED.equals(picked);
        if (this == RESUBMIT || choosesMsp || MSPReconcile.ICBCUNSENT.equals(picked)) {
            String open = MSPReconcile.WCB.equals(picked) ? MSPReconcile.WCB : MSPReconcile.NOTSUBMITTED;
            return new StatusChange(open, open, choosesMsp);
        }
        String claim = switch (this) {
            case SETTLE -> MSPReconcile.SETTLED;
            case REVERT_TO_PAID_WITH_EXPLANATION -> MSPReconcile.PAIDWITHEXP;
            default -> picked;
        };
        return new StatusChange(claim, null, false);
    }
}
