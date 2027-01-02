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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingStatus;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * Struts 2Action for Ontario billing deletion by bill number (with bill number known).
 * Soft-deletes a billing record by setting its status to 'D'.
 * Previously used as a {@code <jsp:include>} target in billingONSave.jsp;
 * the delete logic is also called directly by {@link BillingOnSave2Action}.
 *
 * <p>Migrated from {@code billing/CA/ON/billingDeleteWithBillNo.jsp}.
 *
 * <p>In either billing mode, {@code billNo_old} names a claim for the patient on the form.
 * Only a legacy-mode form without a claim number can replace an older {@code billing}
 * record, identified by a positive appointment number.</p>
 *
 * @since 2026-04-08
 */
public class BillingDeleteWithBillNo2Action extends ActionSupport {

    /** Struts result for a claim that was billed or settled and so cannot be replaced. */
    private static final String CANNOT_DELETE = "cannotDelete";

    private final SecurityInfoManager securityInfoManager;
    private final BillingDao billingDao;
    private final BillingCorrectionRecordService correctionPrep;
    private final transient PlatformTransactionManager transactionManager;

    public BillingDeleteWithBillNo2Action(SecurityInfoManager securityInfoManager,
                                          BillingDao billingDao,
                                          BillingCorrectionRecordService correctionPrep,
                                          PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.billingDao = billingDao;
        this.correctionPrep = correctionPrep;
        this.transactionManager = transactionManager;
    }

    @Override
    public String execute() {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        // The standalone action needs the same transaction boundary the save already provides.
        return new TransactionTemplate(transactionManager).execute(tx ->
                deleteBillingByBillNo(request, loggedInInfo, securityInfoManager, billingDao, correctionPrep));
    }

    /**
     * Performs the delete-by-bill-number logic. Called both from {@link #execute()}
     * and from {@link BillingOnSave2Action} to replace the old {@code <jsp:include>} pattern.
     *
     * @param request        the current HTTP request
     * @param loggedInInfo the authenticated user context
     * @param securityInfoManager security gate used for defense-in-depth when
     *        called outside {@link #execute()}
     * @param billingDao the billing DAO
     * @param correctionPrep the billing-correction prep service
     * @return Struts result name: {@code "success"}, {@code "cannotDelete"}, or {@code "error"}
     */
    public static String deleteBillingByBillNo(HttpServletRequest request,
                                               LoggedInInfo loggedInInfo,
                                               SecurityInfoManager securityInfoManager,
                                               BillingDao billingDao,
                                               BillingCorrectionRecordService correctionPrep) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        String claimNo = request.getParameter("billNo_old");
        if (claimNo != null && !claimNo.isEmpty() && !"null".equals(claimNo)) {
            return BillingDeleteNoAppt2Action.unbillNamedClaim(
                    request, claimNo, loggedInInfo, securityInfoManager, correctionPrep);
        }
        if ("true".equals(CarlosProperties.getInstance().getProperty("isNewONbilling", ""))) {
            return SUCCESS;
        }
        return replaceLegacyBill(request, loggedInInfo, securityInfoManager, billingDao);
    }

    private static String replaceLegacyBill(HttpServletRequest request, LoggedInInfo loggedInInfo,
                                            SecurityInfoManager security, BillingDao billingDao) {
        String appointmentNo = request.getParameter("appointment_no");
        if (appointmentNo == null || appointmentNo.isEmpty()) {
            return SUCCESS;
        }
        int apptNo;
        try {
            apptNo = Integer.parseInt(appointmentNo);
        } catch (NumberFormatException _) {
            MiscUtils.getLogger().warn("Invalid appointment number for Ontario bill replacement");
            return ERROR;
        }
        // Zero is shared by bills made without an appointment.
        if (apptNo <= 0) {
            return SUCCESS;
        }
        List<Billing> bills = billingDao.findForUpdateByAppointmentNo(apptNo);
        if (bills.isEmpty()) {
            return SUCCESS;
        }
        Billing bill = bills.getLast();
        // The appointment may have been reassigned since this bill was created.
        String patient = ViewBillingOnHistory2Action.auditPatientNumber(request.getParameter("demographic_no"));
        if (patient == null || !patient.equals(String.valueOf(bill.getDemographicNo()))) {
            return ERROR;
        }
        PatientRecordAccess.require(security, loggedInInfo, patient, "_billing", "w");
        SpringUtils.getBean(BillingCorrectionAccessService.class)
                .requireProviderAndPatient(loggedInInfo, bill.getProviderNo(), bill.getDemographicNo());
        String status = bill.getStatus();
        if (status == null || status.isEmpty() || status.startsWith("B") || BillingStatus.isSubmittedOrSettled(status)) {
            return CANNOT_DELETE;
        }
        bill.setStatus("D");
        billingDao.merge(bill);
        return SUCCESS;
    }
}
