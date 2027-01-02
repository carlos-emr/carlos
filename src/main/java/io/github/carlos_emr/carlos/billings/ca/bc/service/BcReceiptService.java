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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingUpdateBilling2Action.java and MSPReconcile.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillRecipients;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Recipient;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Changes who gets a receipt in British Columbia and what the clinic noted on it.
 *
 * @since 2026-12-31
 */
@Service
public class BcReceiptService {

    /** How an update ended. Nothing is stored unless it is {@link #UPDATED}. */
    public enum Outcome { UPDATED, UNKNOWN_INVOICE, SEVERAL_PATIENTS }

    private final SecurityInfoManager rights;
    private final BillingDao invoices;
    private final BillRecipientsDao recipients;
    private final BcClaimNoteService notes;

    public BcReceiptService(SecurityInfoManager rights, BillingDao invoices, BillRecipientsDao recipients,
                            BcClaimNoteService notes) {
        this.rights = rights;
        this.invoices = invoices;
        this.recipients = recipients;
        this.notes = notes;
    }

    /**
     * Stores the recipient with every invoice of the receipt: a private bill is one invoice for each service, and
     * writing one of them would split it between two recipients. The note belongs to the first invoice alone.
     *
     * @param receipt the invoice from which the update was sent
     * @param others  the other invoices of the receipt
     * @throws SecurityException if the user may not change bills of this patient
     */
    @Transactional
    public Outcome update(LoggedInInfo user, int receipt, Collection<Integer> others, Recipient recipient, String note) {
        // Locked in the order of their numbers: two updates of one receipt then wait for each other.
        TreeSet<Integer> numbers = new TreeSet<>(others);
        numbers.add(receipt);
        Set<Integer> patients = new HashSet<>();
        for (int number : numbers) {
            Billing invoice = invoices.findForUpdate(number);
            if (invoice == null) {
                return Outcome.UNKNOWN_INVOICE;
            }
            patients.add(invoice.getDemographicNo());
        }
        if (patients.size() != 1) {
            return Outcome.SEVERAL_PATIENTS;
        }
        requireAccess(user, patients.iterator().next());
        numbers.forEach(number -> store(number, recipient));
        notes.addToInvoice(receipt, user.getLoggedInProviderNo(), note);
        return Outcome.UPDATED;
    }

    private void requireAccess(LoggedInInfo user, int patient) {
        if (!rights.hasPrivilege(user, "_billing", SecurityInfoManager.WRITE, String.valueOf(patient))
                || !rights.isAllowedAccessToPatientRecord(user, patient)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
    }

    private void store(int invoice, Recipient recipient) {
        Date now = Date.from(Instant.now());
        List<BillRecipients> stored = recipients.findByBillingNo(invoice);
        if (stored.isEmpty()) {
            BillRecipients entered = new BillRecipients();
            entered.setBillingNo(invoice);
            entered.setCreationTime(now);
            fill(entered, recipient, now);
            recipients.persist(entered);
            return;
        }
        for (BillRecipients entered : stored) {
            fill(entered, recipient, now);
            recipients.merge(entered);
        }
    }

    private static void fill(BillRecipients entered, Recipient recipient, Date now) {
        entered.setName(recipient.name());
        entered.setAddress(recipient.address());
        entered.setCity(recipient.city());
        entered.setProvince(recipient.province());
        entered.setPostal(recipient.postal().toUpperCase(Locale.ROOT));
        entered.setUpdateTime(now);
    }
}
