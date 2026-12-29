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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingStatus;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 2Action for Ontario billing deletion by bill number (with bill number known).
 * Soft-deletes a billing record by setting its status to 'D'.
 * Previously used as a {@code <jsp:include>} target in billingONSave.jsp;
 * the delete logic is also called directly by {@link BillingOnSaveController}.
 *
 * <p>Migrated from {@code billing/CA/ON/billingDeleteWithBillNo.jsp}.
 *
 * <p>With new Ontario billing ({@code isNewONbilling=true}, the default) the claim replaced
 * is only ever the one the form names in {@code billNo_old}, a {@code billing_on_cheader1}
 * id. It is deleted through {@link BillingCorrectionRecordService#unbillClaim(int, String)},
 * which reads the stored status under a row lock and refuses a billed or settled claim.
 * The legacy {@code billing} table is searched by appointment number only in legacy mode,
 * where the bill found is also the one deleted: its ids are not claim ids, and appointment
 * {@code 0} (a bill made without an appointment) matches every such bill.</p>
 *
 * @since 2026-04-08
 */
@PageController
public class BillingDeleteWithBillNoController extends PageSupport {

    /** Struts result for a claim that was billed or settled and so cannot be replaced. */
    private static final String CANNOT_DELETE = "cannotDelete";

    private final SecurityInfoManager securityInfoManager;
    private final BillingDao billingDao;
    private final BillingCorrectionRecordService correctionPrep;

    public BillingDeleteWithBillNoController(SecurityInfoManager securityInfoManager,
                                          BillingDao billingDao,
                                          BillingCorrectionRecordService correctionPrep) {
        this.securityInfoManager = securityInfoManager;
        this.billingDao = billingDao;
        this.correctionPrep = correctionPrep;
    }
    @RequestMapping(path = "/billing/CA/ON/BillingDeleteWithBillNo", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingDeleteWithBillNo.jsp")
    @Outcome(name = "cannotDelete", view = "/WEB-INF/jsp/billing/CA/ON/billingCannotDelete.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/billing/CA/ON/billingCannotDelete.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        return deleteBillingByBillNo(request, loggedInInfo, securityInfoManager, billingDao, correctionPrep);
    }

    /**
     * Performs the delete-by-bill-number logic. Called both from {@link #execute()}
     * and from {@link BillingOnSaveController} to replace the old {@code <jsp:include>} pattern.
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
        return deleteBillingByBillNoAfterPrivilege(
                request, loggedInInfo.getLoggedInProviderNo(), billingDao, correctionPrep);
    }

    private static String deleteBillingByBillNoAfterPrivilege(HttpServletRequest request, String curUserNo,
                                                              BillingDao billingDao,
                                                              BillingCorrectionRecordService correctionPrep) {
        String apptNoStr = request.getParameter("appointment_no");
        String billNoParam = request.getParameter("billNo_old");
        String billStatusParam = request.getParameter("billStatus_old");

        String billNo = (billNoParam != null && !billNoParam.isEmpty() && !"null".equals(billNoParam)) ? billNoParam : "";
        String billCode = (billStatusParam != null) ? billStatusParam : " ";

        CarlosProperties props = CarlosProperties.getInstance();
        boolean newOnBilling = props.getProperty("isNewONbilling", "").equals("true");

        // Only legacy mode finds the bill to replace by appointment, in the legacy table it then
        // deletes from. New billing names the claim it replaces; a legacy id is not a claim id.
        if (billNo.isEmpty() && !newOnBilling && apptNoStr != null && !apptNoStr.isEmpty()) {
            int apptNo;
            try {
                apptNo = Integer.parseInt(apptNoStr);
            } catch (NumberFormatException e) {
                MiscUtils.getLogger().error("Invalid appointment_no: {}", LogSafe.sanitize(apptNoStr), e);
                return ERROR;
            }
            // Appointment 0 is a bill made without an appointment: it identifies no earlier bill.
            if (apptNo > 0) {
                for (Billing b : billingDao.findByAppointmentNo(apptNo)) {
                    billCode = b.getStatus();
                    billNo = b.getId().toString();
                }
            }
        }

        // No bill identified, so there is nothing to replace. A new bill's form posts billStatus_old as an
        // empty string, which the legacy status check below would refuse, and BillingOnSaveController treats anything
        // but success as a failed replacement and rolls the new bill back.
        if (billNo.isEmpty() || "null".equals(billNo)) {
            return SUCCESS;
        }

        if (newOnBilling) {
            int headerId;
            try {
                headerId = Integer.parseInt(billNo);
            } catch (NumberFormatException _) {
                // Not the exception: its message repeats the raw parameter.
                MiscUtils.getLogger().error("Invalid billNo: {}", LogSafe.sanitize(billNo));
                return ERROR;
            }
            // The stored status decides, read under a row lock: the posted billStatus_old is
            // only what the form was opened with, so it is not consulted here. A billed or
            // settled claim was sent to the Ministry, so replacing it would send the service a
            // second time; a claim already deleted (unbilled since the form was opened) leaves
            // nothing to replace.
            switch (correctionPrep.unbillClaim(headerId, curUserNo)) {
                case DELETED, ALREADY_DELETED:
                    return SUCCESS;
                case REFUSED_BILLED_OR_SETTLED:
                    return CANNOT_DELETE;
                default:
                    return ERROR;
            }
        }

        // Legacy mode keeps OSCAR's check of the posted (or appointment-found) status, then
        // checks the stored one before writing.
        if (billCode == null || billCode.isEmpty() || billCode.startsWith("B")) {
            return CANNOT_DELETE;
        }
        try {
            Billing b = billingDao.find(Integer.parseInt(billNo));
            if (b == null) {
                return ERROR;
            }
            if (BillingStatus.isSubmittedOrSettled(b.getStatus())) {
                return CANNOT_DELETE;
            }
            b.setStatus("D");
            billingDao.merge(b);
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().error("Invalid billNo: {}", LogSafe.sanitize(billNo), e);
            return ERROR;
        }

        return SUCCESS;
    }
}
