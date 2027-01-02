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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.appt.ApptStatusData;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingStatus;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService;

/**
 * Struts 2Action for Ontario billing removal (unbill) from the schedule's "-B" link.
 * Soft-deletes the appointment's billing records by setting status to 'D' and rolls back
 * the appointment status. Refreshes the schedule page via BroadcastChannel.
 *
 * <p>Nothing is deleted when any of the appointment's claims is billed (B) or settled (S),
 * judged from the stored status of every claim, the same rule as Billing History ▸ Unbill
 * ({@link BillingStatus#isSubmittedOrSettled(String)}). Every claim is checked, not only the
 * last one the database returns: deleting a submitted or settled claim would reopen its
 * appointment for billing, and the visit could be sent to the Ministry a second time.</p>
 *
 * <p>The appointment row is locked first, and the claims and the appointment's status change
 * commit together in that one transaction. The bill save takes the same lock before it inserts a
 * claim for the appointment, so an unbill and a save of one appointment run one after the other:
 * the unbill can no longer miss a claim being saved and reopen the appointment it bills.</p>
 *
 * <p>Migrated from {@code billing/CA/ON/billingDeleteWithoutNo.jsp}.
 *
 * @since 2026-04-08
 */
public class BillingDeleteWithoutNo2Action extends ActionSupport {

    /** Struts result name, and the request attribute the cannot-delete JSP tests, for a refused unbill. */
    private static final String CANNOT_DELETE = "cannotDelete";

    private final SecurityInfoManager securityInfoManager;
    private final BillingDao billingDao;
    private final AppointmentArchiveDao appointmentArchiveDao;
    private final OscarAppointmentDao appointmentDao;
    private final BillingCorrectionRecordService correctionPrep;
    private final transient PlatformTransactionManager transactionManager;

    public BillingDeleteWithoutNo2Action(SecurityInfoManager securityInfoManager,
                                         BillingDao billingDao,
                                         AppointmentArchiveDao appointmentArchiveDao,
                                         OscarAppointmentDao appointmentDao,
                                         BillingCorrectionRecordService correctionPrep,
                                         PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.billingDao = billingDao;
        this.appointmentArchiveDao = appointmentArchiveDao;
        this.appointmentDao = appointmentDao;
        this.correctionPrep = correctionPrep;
        this.transactionManager = transactionManager;
    }
    @Override
    public String execute() {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        String apptNoStr = request.getParameter("appointment_no");
        String curUserNo = loggedInInfo.getLoggedInProviderNo();

        int apptNo;
        try {
            apptNo = Integer.parseInt(apptNoStr);
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().error("Invalid appointment_no: {}", LogSafe.sanitize(apptNoStr), e);
            return ERROR;
        }

        return new TransactionTemplate(transactionManager).execute(tx -> {
            String result = unbill(request, apptNo, curUserNo);
            if (!SUCCESS.equals(result)) {
                // Nothing is meant to change on a refusal; make sure nothing does.
                tx.setRollbackOnly();
            }
            return result;
        });
    }

    /** Runs inside the unbill's transaction: lock the appointment, unbill its claims, reopen it. */
    private String unbill(HttpServletRequest request, int apptNo, String curUserNo) {
        // Locked first, before any claim is read (see the class comment). The appointment is null
        // when it is gone, and its claims are still unbilled as before.
        Appointment appt = appointmentDao.findForUpdate(apptNo);

        // Legacy `billing` table rows for the appointment. Every row is checked, not only the
        // last one returned: an appointment can carry several, in no set order.
        List<Billing> billings = billingDao.findByAppointmentNo(apptNo);
        String billNo = "";
        for (Billing b : billings) {
            SpringUtils.getBean(BillingCorrectionAccessService.class).requireProviderAndPatient(
                    LoggedInInfo.getLoggedInInfoFromSession(request), b.getProviderNo(), b.getDemographicNo());
            if (BillingStatus.isSubmittedOrSettled(b.getStatus())) {
                request.setAttribute(CANNOT_DELETE, Boolean.TRUE);
                return CANNOT_DELETE;
            }
            billNo = b.getId().toString();
        }

        int rowsAffected = 0;
        CarlosProperties props = CarlosProperties.getInstance();
        if (props.getProperty("isNewONbilling", "").equals("true")) {
            // Refuses, and changes nothing, when any claim on the appointment is billed or
            // settled: a claim already sent to the Ministry must not be deleted and its
            // appointment reopened for billing again.
            var access = SpringUtils.getBean(BillingCorrectionAccessService.class);
            var actor = LoggedInInfo.getLoggedInInfoFromSession(request);
            for (var header : SpringUtils.getBean(BillingONCHeader1Dao.class).findForUpdateByAppointmentNo(apptNo)) {
                access.require(actor, header, header.getProviderNo(), header.getClinic());
            }
            switch (correctionPrep.unbillAppointmentClaims(apptNo, curUserNo)) {
                case DELETED:
                    rowsAffected = 1;
                    break;
                case REFUSED_BILLED_OR_SETTLED:
                    request.setAttribute(CANNOT_DELETE, Boolean.TRUE);
                    return CANNOT_DELETE;
                default:
                    return ERROR;
            }
        } else {
            if (!billNo.isEmpty()) {
                try {
                    Billing b = billingDao.find(Integer.parseInt(billNo));
                    if (b != null) {
                        b.setStatus("D");
                        billingDao.merge(b);
                        rowsAffected = 1;
                    }
                } catch (NumberFormatException e) {
                    MiscUtils.getLogger().error("Invalid billNo: {}", LogSafe.sanitize(billNo), e);
                }
            }
        }

        if (rowsAffected > 0) {
            if (appt != null) {
                // Reopen from the status the appointment has now, read under the lock; the status the
                // schedule posted is only what that page showed when it was drawn.
                String current = appt.getStatus() != null ? appt.getStatus() : request.getParameter("status");
                String unbillStatus = new ApptStatusData().unbillStatus(current);
                appointmentArchiveDao.archiveAppointment(appt);
                appt.setStatus(unbillStatus);
                appt.setLastUpdateUser(curUserNo);
                appointmentDao.merge(appt);
            }
            return SUCCESS;
        }

        return ERROR;
    }
}
