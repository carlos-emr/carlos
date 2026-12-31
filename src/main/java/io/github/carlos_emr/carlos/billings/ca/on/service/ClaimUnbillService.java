/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.appt.ApptStatusData;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingStatus;

/**
 * Takes a bill back before it is sent: one bill of the billing history, or those of an appointment, which is then open
 * for billing again.
 *
 * <p>The stored status decides, read under a lock. A billed or settled claim was sent to the Ministry, so deleting it
 * would let the visit be sent a second time.</p>
 *
 * @since 2026-12-31
 */
@Service
public class ClaimUnbillService {

    private static final String DELETED = "D";

    private final BillingCorrectionRecordService claims;
    private final BillingDao olderBills;
    private final OscarAppointmentDao appointments;
    private final AppointmentArchiveDao appointmentArchive;

    public ClaimUnbillService(BillingCorrectionRecordService claims, BillingDao olderBills,
                              OscarAppointmentDao appointments, AppointmentArchiveDao appointmentArchive) {
        this.claims = claims;
        this.olderBills = olderBills;
        this.appointments = appointments;
        this.appointmentArchive = appointmentArchive;
    }

    /**
     * Takes back one bill of the billing history. The history lists claims, whatever {@code isNewONbilling} says: the older
     * table {@code billing} counts its own numbers, so the same number there is a bill of somebody else.
     *
     * @param demographicNo the patient whose history it is; a claim of another patient is not found
     * @param providerNo    who takes the bill back, for the record of the change
     */
    @Transactional
    public UnbillOutcome unbill(int claimNo, int demographicNo, String providerNo) {
        return claims.unbillClaimOfPatient(claimNo, demographicNo, providerNo);
    }

    /**
     * Takes back every bill of an appointment, or none if one of them is billed or settled.
     *
     * @param shownStatus the status of the appointment on the page; it counts only where none is stored
     * @param providerNo  who takes the bills back, for the record of the change
     */
    @Transactional
    public UnbillOutcome unbillAppointment(int appointmentNo, String shownStatus, String providerNo) {
        if (appointmentNo <= 0) {
            // A bill without an appointment is stored with the number 0. Those bills belong together in nothing else.
            return UnbillOutcome.NOT_FOUND;
        }
        // Locked before any bill is read. The save of a bill takes the same lock, so this cannot miss a bill that is being
        // saved and reopen the appointment that it bills. The bills of an appointment that is gone are taken back as well.
        Appointment appointment = appointments.findForUpdate(appointmentNo);
        List<Billing> older = olderBills.findForUpdateByAppointmentNo(appointmentNo);
        if (older.stream().anyMatch(bill -> BillingStatus.isSubmittedOrSettled(bill.getStatus()))) {
            return UnbillOutcome.REFUSED_BILLED_OR_SETTLED;
        }
        // Whatever isNewONbilling says: "B" always saves a claim. An appointment that is opened while its claim is still
        // there can be billed again, and the visit is claimed twice.
        UnbillOutcome claimed = claims.unbillAppointmentClaims(appointmentNo, providerNo);
        if (claimed == UnbillOutcome.REFUSED_BILLED_OR_SETTLED) {
            return claimed;
        }
        UnbillOutcome outcome = usesClaims() || older.isEmpty() ? claimed : deleteAll(older);
        if (outcome == UnbillOutcome.DELETED && appointment != null) {
            reopen(appointment, shownStatus, providerNo);
        }
        return outcome;
    }

    private static boolean usesClaims() {
        return "true".equals(CarlosProperties.getInstance().getProperty("isNewONbilling", ""));
    }

    private UnbillOutcome deleteAll(List<Billing> bills) {
        bills.stream().filter(bill -> !DELETED.equals(bill.getStatus())).forEach(this::delete);
        // Also when all of them were deleted before: an appointment can be billed again after that, and the page tells the
        // user that its bill is removed, so it must not stay billed.
        return UnbillOutcome.DELETED;
    }

    private void delete(Billing locked) {
        locked.setStatus(DELETED);
        olderBills.merge(locked);
    }

    private void reopen(Appointment locked, String shownStatus, String providerNo) {
        String status = new ApptStatusData().unbillStatus(locked.getStatus() != null ? locked.getStatus() : shownStatus);
        appointmentArchive.archiveAppointment(locked);
        locked.setStatus(status);
        locked.setLastUpdateUser(providerNo);
        appointments.merge(locked);
    }
}
