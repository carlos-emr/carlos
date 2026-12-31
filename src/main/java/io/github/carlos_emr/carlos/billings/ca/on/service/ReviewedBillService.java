/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.OptionalInt;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.appt.ApptStatusData;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimSubmissionService.BillingClaimSubmission;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimSubmissionService.Payment;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimSubmissionService.SaveResult;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * Saves the bill of the review page with everything that belongs to it: the claim with its items and payment, the status
 * of the appointment, and the deletion of the bill that it replaces. All of it is stored, or nothing.
 *
 * @since 2026-04-08
 */
@Service
public class ReviewedBillService {

    private final BillingClaimSubmissionService claims;
    private final ReplacedBillRemovalService replacedBills;
    private final TransactionTemplate transaction;

    public ReviewedBillService(BillingClaimSubmissionService claims, ReplacedBillRemovalService replacedBills,
                               PlatformTransactionManager transactionManager) {
        this.claims = claims;
        this.replacedBills = replacedBills;
        this.transaction = new TransactionTemplate(transactionManager);
        // The replaced bill is read last. It must be read as it is then, not as it was when this bill was begun: its items
        // are written back whole, and a colleague may have corrected them in between.
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * Saves the bill.
     *
     * @param form       the request of the review page; the names of its fields carry the numbers of the services
     * @param providerNo who saves the bill
     * @param claim      the claim on the review page, so that it can be sent again only if the transaction was rolled back;
     *                   {@code null} for a request without a token
     * @return the number of the bill, or empty if nothing was saved for a reason that only the log has
     * @throws BillingValidationException with the reason for the user; nothing was saved
     */
    public OptionalInt save(HttpServletRequest form, Payment payment, String providerNo, FormSubmissionGuard.Claim claim) {
        BillingClaimSubmission bill = claims.getSubmission(form, payment);
        SaveResult saved = transaction.execute(status -> {
            if (claim != null) {
                claim.storageStarted();
            }
            return saveAll(form, bill, payment, providerNo, status);
        });
        return saved != null && saved.saved() ? OptionalInt.of(saved.billingId()) : OptionalInt.empty();
    }

    private SaveResult saveAll(HttpServletRequest form, BillingClaimSubmission bill, Payment payment, String providerNo,
                               TransactionStatus status) {
        String appointmentNo = form.getParameter("appointment_no");
        boolean forAppointment = StringUtils.isNotEmpty(appointmentNo) && !"0".equals(appointmentNo);
        if (forAppointment) {
            // Before the claim is inserted, as the schedule locks it before it reads the claims of the appointment that it
            // reopens: it can then not miss this claim.
            claims.lockAppointment(appointmentNo);
        }
        SaveResult saved = claims.saveBillingWithExtAndPayee(bill, form, form.getParameter("xml_billtype"), payee(form), payment);
        if (saved == null || !saved.saved()) {
            status.setRollbackOnly();
            return saved;
        }
        if (forAppointment) {
            String billed = new ApptStatusData().billStatus(claims.getApptStatus(appointmentNo));
            if (!claims.updateApptStatus(appointmentNo, billed, providerNo)) {
                throw new BillingValidationException("The appointment could not be updated. The bill was not saved.");
            }
        }
        if (replacedBills.remove(form.getParameter("billNo_old"), form.getParameter("billStatus_old"), appointmentNo, providerNo)
                != ReplacedBillRemovalService.Outcome.GONE) {
            throw new BillingValidationException("The original bill could not be replaced. The new bill was not saved.");
        }
        return saved;
    }

    /** The name that the user has typed, or the one that the page was opened with. */
    private static String payee(HttpServletRequest form) {
        String typed = form.getParameter("payeename");
        return StringUtils.isBlank(typed) ? form.getParameter("payeename1") : typed;
    }
}
