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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingViewBean.java and BillingView2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillRecipients;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Diagnosis;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Names;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Recipient;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Reads a stored bill in British Columbia for the pages that show it.
 *
 * @since 2026-12-31
 */
@Service
public class BcBillViewLoader {

    private static final String REGION = "BC";

    private final BillingDao invoices;
    private final BcBillLineLoader lines;
    private final BillRecipientsDao recipients;
    private final BcClaimNoteService notes;
    private final BillingPreferencesService preferences;
    private final DemographicManager patients;
    private final BcBillTextLoader texts;

    public BcBillViewLoader(BillingDao invoices, BcBillLineLoader lines, BillRecipientsDao recipients,
                            BcClaimNoteService notes, BillingPreferencesService preferences,
                            DemographicManager patients, BcBillTextLoader texts) {
        this.invoices = invoices;
        this.lines = lines;
        this.recipients = recipients;
        this.notes = notes;
        this.preferences = preferences;
        this.patients = patients;
        this.texts = texts;
    }

    /**
     * @param numbers the invoice, or all invoices of a receipt with the one first that says who was seen, when and by whom
     * @return nothing if the first invoice, or its patient, is unknown
     */
    public Optional<BcBillViewModel> load(LoggedInInfo user, List<Integer> numbers) {
        List<Object[]> rows = invoices.findBillings(numbers.getFirst());
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Billingmaster claim = (Billingmaster) rows.getLast()[0];
        Billing invoice = (Billing) rows.getLast()[1];
        Demographic patient = patients.getDemographic(user, invoice.getDemographicNo());
        if (patient == null) {
            return Optional.empty();
        }
        return Optional.of(new BcBillViewModel(invoice, claim, patient,
                TeleplanClaimFields.patientNumber(patient, REGION), names(invoice, claim),
                numbers.stream().flatMap(number -> lines.ofInvoice(number).stream()).toList(),
                recipient(numbers.getFirst(), patient), notes.forTheClinic(claim.getBillingmasterNo()),
                notes.toMsp(claim.getBillingmasterNo()), preferences.payeeOfReceipts(invoice.getProviderNo()), numbers));
    }

    private Names names(Billing invoice, Billingmaster claim) {
        return new Names(texts.practitioner(invoice.getApptProviderNo()), texts.practitioner(invoice.getProviderNo()),
                texts.practitioner(invoice.getCreator()),
                Stream.of(claim.getDxCode1(), claim.getDxCode2(), claim.getDxCode3())
                        .map(code -> new Diagnosis(code, texts.diagnosis(code))).toList());
    }

    /** Whom somebody entered on the receipt, otherwise the patient. */
    private Recipient recipient(int number, Demographic patient) {
        List<BillRecipients> entered = recipients.findByBillingNo(number);
        if (entered.isEmpty()) {
            return new Recipient(patient.getFirstName() + " " + patient.getLastName(), patient.getAddress(),
                    patient.getCity(), ISO36612.forAddress(patient.getProvince()), patient.getPostal());
        }
        BillRecipients newest = entered.getFirst();
        return new Recipient(newest.getName(), newest.getAddress(), newest.getCity(),
                ISO36612.forAddress(newest.getProvince()), newest.getPostal());
    }
}
