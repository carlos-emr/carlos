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

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;


import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.entities.PaymentType;

import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class ViewReceivePaymentController
        extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    public ViewReceivePaymentController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/billing/CA/BC/viewReceivePaymentAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/receivePayment.jsp")
    public String execute(HttpServletRequest request, @ModelAttribute ReceivePaymentForm form) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        request.setAttribute("paymentMethodList", manualPaymentTypes());
        form.setBillingmasterNo(request.getParameter("lineNo"));
        form.setBillNo(request.getParameter("billNo"));
        request.setAttribute("formSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_BC_PAYMENT, form.getBillNo() + ":" + form.getBillingmasterNo()));
        return SUCCESS;
    }

    /**
     * The payment methods a front-desk user can record by hand. ELECTRONIC is an MSP remittance
     * type that only the reconciliation import writes, so it is never offered here.
     *
     * @return a new list of payment types without ELECTRONIC
     */
    static List<PaymentType> manualPaymentTypes() {
        List<PaymentType> paymentTypes = new BillingViewBean().getPaymentTypes();
        // Removing by index while counting up skipped the entry after each removal.
        paymentTypes.removeIf(tp -> "ELECTRONIC".equals(tp.getPaymentType()));
        return paymentTypes;
    }
}
