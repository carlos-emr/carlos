/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * View gate for {@code billing/CA/BC/billingCorrection.jsp}. Enforces
 * {@code _billing} {@code w} privilege before forwarding to the
 * JSP at its {@code /WEB-INF/jsp/} location. Created as part of the BC
 * billing migration to gate direct-access paths behind Struts2 actions.
 *
 * <p>When the request names an invoice, the page is handed its number as
 * {@link BcCorrectionStaging#INVOICE_NUMBER_ATTRIBUTE} and its state as
 * {@link BcCorrectionStaging#ROW_STATE_ATTRIBUTE} (issue #7114), which its form posts
 * with the correction, so a correction is refused if the invoice changes while it is being made.</p>
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewBillingCorrectionController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final BillingCorrectionSubmitService submitService;

    /**
     * @param submitService reads the state of the invoice the page shows
     */
    public ViewBillingCorrectionController(SecurityInfoManager securityInfoManager,
                                           BillingCorrectionSubmitService submitService) {
        this.securityInfoManager = securityInfoManager;
        this.submitService = submitService;
    }

    /**
     * Enforces the gate contract (privilege and POST-only where applicable) and
     * forwards to the JSP configured as the Struts {@code success} result. See the
     * class-level Javadoc for the exact privilege requirement.
     *
     * @return the Struts result string
     * @throws Exception if the underlying Struts framework signals an error
     * @since 2026-04-13
     */
    @GetOrPostMapping("/billing/CA/BC/ViewBillingCorrection")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingCorrection.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        // Every invoice number, however many digits it has: an invoice whose state the entry page
        // did not record would be checked only from the validation step on.
        Integer billingNo = BcCorrectionStaging.invoiceNumber(request.getParameter("billing_no"));
        if (billingNo != null) {
            String rowState = submitService.rowState(billingNo);
            // A mistyped number has no invoice to protect: the page comes back empty, to type it again.
            if (rowState != null) {
                BcBillingRequestGuards.requireCorrectionAccess(securityInfoManager,
                        LoggedInInfo.getLoggedInInfoFromSession(request), submitService, billingNo);
            }
            request.setAttribute(BcCorrectionStaging.INVOICE_NUMBER_ATTRIBUTE, billingNo);
            request.setAttribute(BcCorrectionStaging.ROW_STATE_ATTRIBUTE, rowState);
        }
        return SUCCESS;
    }
}
