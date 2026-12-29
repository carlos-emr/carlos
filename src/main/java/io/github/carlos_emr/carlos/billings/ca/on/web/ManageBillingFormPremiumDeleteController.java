/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action to delete premium billing service codes for Ontario billing.
 *
 * <p>Replaces {@code dbManageBillingform_premium_delete.jsp}. Iterates over all
 * request parameter names that contain the word {@code "service"} and removes every
 * {@link io.github.carlos_emr.carlos.commn.model.CtlBillingServicePremium} entry
 * whose service code matches the parameter value.
 *
 * @since 2026-04-05
 */
@PageController
public class ManageBillingFormPremiumDeleteController extends PageSupport {

    private static final long serialVersionUID = 1L;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient BillingFormConfigurationService billingFormConfigurationService;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ManageBillingFormPremiumDeleteController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(BillingFormConfigurationService.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     * @param billingFormConfigurationService BillingFormConfigurationService the injected collaborator
     */
    public ManageBillingFormPremiumDeleteController(SecurityInfoManager securityInfoManager,
            BillingFormConfigurationService billingFormConfigurationService) {
        this.securityInfoManager = securityInfoManager;
        this.billingFormConfigurationService = billingFormConfigurationService;
    }

    /**
     * Deletes premium billing service entries matching the submitted service parameters.
     *
     * @return {@link #NONE} after redirecting, or if the request method is not POST
     * @throws SecurityException if the user lacks {@code _admin.billing} write privilege
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = "/billing/CA/ON/DbManageBillingformPremiumDelete",
            method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() throws Exception {
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        List<String> serviceCodes = new ArrayList<>();
        Enumeration<String> paramNames = request.getParameterNames();
        while (paramNames.hasMoreElements()) {
            String paramName = paramNames.nextElement();
            if (!paramName.contains("service")) {
                continue;
            }
            String serviceCode = request.getParameter(paramName);
            if (serviceCode != null) {
                serviceCodes.add(serviceCode);
            }
        }

        try {
            billingFormConfigurationService.removePremiumServiceCodes(serviceCodes);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to delete premium service codes", e);
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Failed to delete premium service codes");
            return NONE;
        }

        response.sendRedirect(request.getContextPath() + "/billing/CA/ON/ManageBillingform");
        return NONE;
    }
}
