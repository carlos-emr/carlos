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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BcClaimStatus;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcClaimUnbillService;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingRequestGuards;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 2Action for BC billing removal (unbill) from the schedule's and the day sheet's "-B"
 * link. Soft-deletes the appointment's billing records and their Teleplan Billingmaster records,
 * then reopens the appointment for billing. Refreshes the schedule page via BroadcastChannel.
 *
 * <p>Nothing is deleted when any invoice of the appointment, or any of its Teleplan lines, was
 * sent to MSP or paid ({@link BcClaimStatus}), judged from the statuses stored on every row.
 * Before #6880 only an invoice whose status began with B was refused, and the lines were never
 * read, so a settled or paid claim could be deleted and its appointment billed a second time. The
 * appointment is reopened from the status it has now, not the one the schedule posted. Nor is
 * anything deleted while a line still carries a payment received on it, as a part-paid private
 * bill does: the payment report leaves deleted lines out, so the money would drop out of it. The
 * check, the delete and the reopening run in one transaction under row locks
 * ({@link BcClaimUnbillService}).</p>
 *
 * <p>Migrated from {@code billing/CA/BC/billingDeleteWithoutNo.jsp}.
 *
 * @since 2026
 */
@PageController
public final class BillingDeleteWithoutNoController extends PageSupport {

    /** Struts result name, and the request attribute the cannot-delete JSP tests, for a refused unbill. */
    private static final String CANNOT_DELETE = "cannotDelete";
    /** Request attribute telling the cannot-delete JSP that a payment, not a submission, kept the bill. */
    private static final String PAYMENT_RECORDED = "paymentRecorded";

    private final SecurityInfoManager securityInfoManager;
    private final BcClaimUnbillService unbillService;

    /**
     * Creates the action with its collaborators.
     *
     * @param securityInfoManager the privilege check
     * @param unbillService the locked, transactional unbill
     */
    public BillingDeleteWithoutNoController(SecurityInfoManager securityInfoManager,
                                         BcClaimUnbillService unbillService) {
        this.securityInfoManager = securityInfoManager;
        this.unbillService = unbillService;
    }

    @RequestMapping(path = "/billing/CA/BC/BillingDeleteWithoutNo", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingDeleteWithoutNo.jsp")
    @Outcome(name = "cannotDelete", view = "/WEB-INF/jsp/billing/CA/BC/billingCannotDelete.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/billing/CA/BC/billingCannotDelete.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        // The delete is a write: like its Ontario twin, it takes only the form post its pages send.
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        String apptNoStr = request.getParameter("appointment_no");
        int apptNo;
        try {
            apptNo = Integer.parseInt(apptNoStr);
        } catch (NumberFormatException _) {
            // Not the exception: its message repeats the raw parameter, which LogSafe keeps out.
            MiscUtils.getLogger().error("Invalid appointment_no: {}", LogSafe.sanitize(apptNoStr));
            return ERROR;
        }

        return switch (unbillService.unbillAppointment(apptNo, request.getParameter("status"),
                loggedInInfo.getLoggedInProviderNo())) {
            case DELETED -> SUCCESS;
            case REFUSED_SUBMITTED_OR_SETTLED -> {
                request.setAttribute(CANNOT_DELETE, Boolean.TRUE);
                yield CANNOT_DELETE;
            }
            case REFUSED_PAYMENT_RECORDED -> {
                request.setAttribute(CANNOT_DELETE, Boolean.TRUE);
                request.setAttribute(PAYMENT_RECORDED, Boolean.TRUE);
                yield CANNOT_DELETE;
            }
            case NOT_FOUND -> ERROR;
        };
    }
}
