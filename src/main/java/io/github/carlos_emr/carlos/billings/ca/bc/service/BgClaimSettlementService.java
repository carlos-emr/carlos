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
 * Modifications by CARLOS Contributors, 2026: rewritten from MSPReconcile.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.util.UtilMisc;

/**
 * Settles the claims for which MSP paid another amount than the clinic billed and said so with the explanation BG.
 *
 * <p>An internal adjustment of the difference brings the balance of such a claim to nothing.</p>
 *
 * @since 2026-12-31
 */
@Service
public class BgClaimSettlementService {

    private final TeleplanS00Dao remittanceLines;
    private final BillingmasterDAO claims;
    private final TransactionTemplate eachClaim;

    /** @param claims is qualified, because the context has a second one under another name */
    public BgClaimSettlementService(TeleplanS00Dao remittanceLines,
                                    @Qualifier("billingmasterDAO") BillingmasterDAO claims,
                                    PlatformTransactionManager transactions) {
        this.remittanceLines = remittanceLines;
        this.claims = claims;
        this.eachClaim = new TransactionTemplate(transactions);
    }

    /**
     * Settles all of them. Each claim is a transaction of its own: its adjustment and its status are stored together
     * or not at all, and a claim that cannot be adjusted does not hold back the others.
     *
     * @return the numbers of the claims that could not be adjusted because they, or their invoices, are missing
     */
    public List<Integer> settleAll() {
        List<Integer> skipped = new ArrayList<>();
        for (TeleplanS00 line : remittanceLines.findBgs()) {
            // A number that cannot be read is 0 and belongs to no claim of the clinic.
            int claim = UtilMisc.safeParseInt(line.getOfficeNo());
            if (claim <= 0) {
                continue;
            }
            try {
                eachClaim.executeWithoutResult(_ -> settle(claim, line.getBillAmount()));
            } catch (BillingHistoryDAO.MissingBillingLineException _) {
                skipped.add(claim);
            }
        }
        return skipped;
    }

    /** @param billedCents the amount that MSP received, as the remittance states it */
    private void settle(int number, String billedCents) {
        // The lock comes first: an import can pay or refuse the same claim at the same time.
        Billingmaster claim = claims.lockForRemittance(number);
        if (claim == null) {
            throw new BillingHistoryDAO.MissingBillingLineException();
        }
        if (!MSPReconcile.PAIDWITHEXP.equals(claim.getBillingstatus())) {
            return;
        }
        String billed = String.valueOf(UtilMisc.safeParseDouble(billedCents) * .01);
        MSPReconcile balance = new MSPReconcile();
        double owing = balance.getAmountOwing(String.valueOf(number), billed, "");
        if (owing != 0) {
            new BillingHistoryDAO().createBillingHistoryArchive(String.valueOf(number), owing, MSPReconcile.PAYTYPE_IA);
            balance.settleIfBalanced(String.valueOf(number), claim::setBillingstatus);
        }
    }
}
