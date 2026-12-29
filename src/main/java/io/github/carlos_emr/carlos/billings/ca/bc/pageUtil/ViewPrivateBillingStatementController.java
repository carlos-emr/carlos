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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code billing/CA/BC/privateBilling/viewStatement.jsp}. Enforces
 * {@code _billing} {@code r} privilege before forwarding to the
 * JSP at its {@code /WEB-INF/jsp/} location. Created as part of the BC
 * billing migration to gate direct-access paths behind Struts2 actions.
 * Returns 404 on non-BC deployments before rendering the BC statement view.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewPrivateBillingStatementController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewPrivateBillingStatementController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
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
    @RequestMapping(path = "/billing/CA/BC/privateBilling/ViewStatement",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp")
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "Destination has a fixed local route and encoded provider query value; the complete destination is checked by RedirectValidationUtils before redirecting")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        if (!BcBillingRequestGuards.requireBcProvince(CurrentRequest.getResponse())) {
            return NONE;
        }

        if (request.getAttribute("bills") != null) return SUCCESS;
        String provider = request.getParameter("providerId");
        String destination = request.getContextPath() + "/billing/CA/BC/reprocessBill?showPRIV=show";
        if (provider != null && !provider.isBlank() && !"%".equals(provider)) {
            destination += "&providerview=" + java.net.URLEncoder.encode(provider, java.nio.charset.StandardCharsets.UTF_8);
        }
        if (!io.github.carlos_emr.carlos.utility.RedirectValidationUtils.isValidRelativeRedirect(destination)) {
            CurrentRequest.getResponse().sendError(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        CurrentRequest.getResponse().sendRedirect(destination);
        return NONE;
    }
}
