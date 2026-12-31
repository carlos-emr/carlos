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
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * View gate for {@code billing/CA/BC/billingCorrectionReview.jsp}. Enforces
 * {@code _billing} {@code w} privilege before forwarding to the
 * JSP at its {@code /WEB-INF/jsp/} location. Created as part of the BC
 * billing migration to gate direct-access paths behind Struts2 actions.
 *
 * <p>Shows the correction named by its {@link BcCorrectionStaging} key (issue #7114), handing its
 * beans to the page as request attributes, never from the login-wide session, and issues the
 * page's once-only {@link FormSubmissionGuard} token. A key that names no staged correction ends
 * on the correction result page as an expired correction.</p>
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewBillingCorrectionReviewController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final BillingCorrectionSubmitService submitService;

    public ViewBillingCorrectionReviewController(SecurityInfoManager securityInfoManager,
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
    @GetOrPostMapping("/billing/CA/BC/ViewBillingCorrectionReview")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingCorrectionReview.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/billing/CA/BC/billingCorrectionSubmit.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        BcCorrectionStaging.StagedCorrection correction = BcCorrectionStaging.find(request);
        if (correction == null) {
            request.setAttribute(BillingCorrectionSubmitController.EXPIRED_ATTRIBUTE, Boolean.TRUE);
            request.setAttribute("correctionError", Boolean.TRUE);
            return ERROR;
        }
        BcBillingRequestGuards.requireCorrectionAccess(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request),
                submitService, ViewBillingCorrectionValidController.invoiceNumber(correction.data().getBilling_no()));
        // The names the review page's jsp:useBean declarations look up, in request scope.
        request.setAttribute("billing", correction.billing());
        request.setAttribute("billingDataBean", correction.data());
        request.setAttribute("billingPatientDataBean", correction.patient());
        String key = request.getParameter(BcCorrectionStaging.KEY_PARAMETER);
        request.setAttribute(BcCorrectionStaging.KEY_PARAMETER, key);
        request.setAttribute("formSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_BC_CORRECTION, key));
        return SUCCESS;
    }
}
