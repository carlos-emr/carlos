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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingReProcessBillController.java and adjustBill.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTypeFragmentViewModel;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;

/**
 * The claim that Adjust Bill shows.
 *
 * @param correspondenceNote the note that goes to MSP
 * @param messageNote        the note of the clinic
 * @param billTransactions   transaction history view model for {@code billTransactions.jsp}
 * @param billTypeFragment   status drop-down view model for {@code billType_frag.jsp}
 * @since 2003-03-14
 */
public record AdjustBillViewModel(Billingmaster claim, Billing invoice, String correspondenceNote, String messageNote,
                                  BillTransactionsViewModel billTransactions,
                                  BillTypeFragmentViewModel billTypeFragment) {

    /** What the save compares with the stored claim, so that nobody overwrites a change that they have not seen. */
    public String version() {
        return LegacyBillingCorrectionVersion.bcAdjustment(invoice, claim, correspondenceNote, messageNote);
    }

    public DebitReference debit() {
        return DebitReference.of(claim.getOriginalClaim());
    }
}
