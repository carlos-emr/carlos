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

import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingStatusTypesDao;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPBillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTypeFragmentViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Reads a claim for Adjust Bill.
 *
 * @since 2003-03-14
 */
@Service
public class AdjustBillLoader {

    private static final String[] STATUS_CODES = {"W", "O", "P", "N", "X", "T", "D"};

    private final BillingDao invoices;
    private final BillingmasterDAO claims;
    private final BillingNoteDao notes;
    private final SecurityInfoManager rights;
    private final BillingStatusTypesDao statusTypes;
    private final BillTransactionsViewModelAssembler billTransactions;

    public AdjustBillLoader(@Qualifier("billingBCDaoImpl") BillingDao invoices, @Qualifier("billingmasterDAO") BillingmasterDAO claims,
            BillingNoteDao notes, SecurityInfoManager rights, BillingStatusTypesDao statusTypes,
            BillTransactionsViewModelAssembler billTransactions) {
        this.invoices = invoices;
        this.claims = claims;
        this.notes = notes;
        this.rights = rights;
        this.statusTypes = statusTypes;
        this.billTransactions = billTransactions;
    }

    /**
     * @return nothing if there is no such claim
     * @throws SecurityException if the user may not bill for the patient
     */
    @Transactional(readOnly = true)
    public Optional<AdjustBillViewModel> open(int number, LoggedInInfo user) {
        Integer invoiceNumber = claims.invoiceNumberForClaim(number);
        Billing invoice = invoiceNumber == null ? null : invoices.find(invoiceNumber.intValue());
        if (invoice == null) {
            return Optional.empty();
        }
        PatientRecordAccess.require(rights, user, String.valueOf(invoice.getDemographicNo()), "_billing", "w");
        Billingmaster claim = claims.findClaim(number);
        if (claim == null) {
            return Optional.empty();
        }
        String claimNumber = Integer.toString(number);
        BillTransactionsViewModel transactions = billTransactions.forBillMasterNo(claimNumber, user);
        BillTypeFragmentViewModel billTypeFragment = BillTypeFragmentViewModel.from(
                statusTypes, claim.getBillingstatus(), STATUS_CODES);
        return Optional.of(new AdjustBillViewModel(claim, invoice,
                new MSPBillingNote(notes).getNote(claimNumber), new BillingNote(notes, claims).getNote(claimNumber),
                transactions, billTypeFragment));
    }
}
