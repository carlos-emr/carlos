/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingStatus;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Marks the bill as deleted that a new bill replaces.
 *
 * <p>With the Ontario billing ({@code isNewONbilling=true}, the default) this is only ever the claim that the form names,
 * a {@code billing_on_cheader1} id. {@link BillingCorrectionRecordService#unbillClaim(int, String)} reads its stored status
 * under a row lock and refuses a claim that is billed or settled. The older {@code billing} table is searched by the number
 * of the appointment only without the Ontario billing, where the bill that is found is also the one that is deleted: its
 * ids are not claim ids, and appointment {@code 0} (a bill made without an appointment) would match every such bill.
 *
 * @since 2026-04-08
 */
@Service
public class ReplacedBillRemovalService {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** What became of the replaced bill. */
    public enum Outcome {
        /** It is deleted, was deleted before, or the new bill replaces none. */
        GONE,
        /** It is billed or settled, so it stays. */
        REFUSED,
        /** It was not found, or its number cannot be read. */
        FAILED
    }

    private final BillingDao olderBills;
    private final BillingCorrectionRecordService claims;

    public ReplacedBillRemovalService(BillingDao olderBills, BillingCorrectionRecordService claims) {
        this.olderBills = olderBills;
        this.claims = claims;
    }

    /**
     * Deletes the replaced bill, in the transaction of the new bill if there is one.
     *
     * @param billNo        the bill as the form names it; missing or empty when the form names none
     * @param shownStatus   the status that the form was opened with; only the older bills are refused because of it
     * @param appointmentNo the appointment of the new bill; may be missing
     * @param providerNo    who replaces the bill, for the record of the change
     */
    @Transactional
    public Outcome remove(String billNo, String shownStatus, String appointmentNo, String providerNo) {
        boolean named = StringUtils.isNotEmpty(billNo) && !"null".equals(billNo);
        if ("true".equals(CarlosProperties.getInstance().getProperty("isNewONbilling", ""))) {
            return named ? removeClaim(billNo, providerNo) : Outcome.GONE;
        }
        return named ? removeOlderBill(billNo, shownStatus) : removeOlderBillOf(appointmentNo);
    }

    private Outcome removeClaim(String billNo, String providerNo) {
        int headerId;
        try {
            headerId = Integer.parseInt(billNo);
        } catch (NumberFormatException _) {
            // Not the exception: its message repeats the value from the request.
            LOGGER.error("Invalid billNo: {}", LogSafe.sanitize(billNo));
            return Outcome.FAILED;
        }
        // The stored status decides, not the one that the form was opened with. A billed or settled claim was sent to the
        // Ministry, so replacing it would send the service a second time. A claim that somebody has deleted since the form
        // was opened leaves nothing to replace.
        return switch (claims.unbillClaim(headerId, providerNo)) {
            case DELETED, ALREADY_DELETED -> Outcome.GONE;
            case REFUSED_BILLED_OR_SETTLED -> Outcome.REFUSED;
            case NOT_FOUND -> Outcome.FAILED;
        };
    }

    private Outcome removeOlderBillOf(String appointmentNo) {
        if (StringUtils.isEmpty(appointmentNo)) {
            return Outcome.GONE;
        }
        int number;
        try {
            number = Integer.parseInt(appointmentNo);
        } catch (NumberFormatException _) {
            LOGGER.error("Invalid appointment_no: {}", LogSafe.sanitize(appointmentNo));
            return Outcome.FAILED;
        }
        // Appointment 0 is a bill made without an appointment: it identifies no earlier bill.
        if (number <= 0) {
            return Outcome.GONE;
        }
        List<Billing> bills = olderBills.findForUpdateByAppointmentNo(number);
        if (bills.isEmpty()) {
            return Outcome.GONE;
        }
        Billing last = bills.getLast();
        return isShownAsBilled(StringUtils.defaultString(last.getStatus())) ? Outcome.REFUSED : removeOlderBill(last);
    }

    private Outcome removeOlderBill(String billNo, String shownStatus) {
        // A form that names a bill without its status is let through to the stored status below.
        if (shownStatus != null && isShownAsBilled(shownStatus)) {
            return Outcome.REFUSED;
        }
        try {
            // Locked, so that a bill which is sent to the Ministry at this moment is seen as billed.
            return removeOlderBill(olderBills.findForUpdate(Integer.parseInt(billNo)));
        } catch (NumberFormatException _) {
            LOGGER.error("Invalid billNo: {}", LogSafe.sanitize(billNo));
            return Outcome.FAILED;
        }
    }

    /** A bill without a status counts as billed: nobody can tell that it was not sent. */
    private static boolean isShownAsBilled(String status) {
        return status.isEmpty() || status.startsWith("B");
    }

    private Outcome removeOlderBill(Billing locked) {
        if (locked == null) {
            return Outcome.FAILED;
        }
        if (BillingStatus.isSubmittedOrSettled(locked.getStatus())) {
            return Outcome.REFUSED;
        }
        locked.setStatus("D");
        olderBills.merge(locked);
        return Outcome.GONE;
    }
}
