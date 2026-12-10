/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.admin.web;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Security gate for the Provider Update admin page.
 *
 * <p>Requires either {@code _admin} or {@code _admin.userAdmin} write privilege and POST.
 * Enforces target-provider authorization and multisite site-assignment boundaries through
 * {@link UserAdminTargetValidator} so site-scoped and delegated administrators cannot update
 * out-of-scope or privileged providers or assign sites outside their own assigned active sites.</p>
 *
 * @since 2026-04-05
 */
public class ProviderUpdate2Action extends ActionSupport {

    private final transient SecurityInfoManager securityInfoManager;
    private final transient UserAdminTargetValidator targetValidator;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ProviderUpdate2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(UserAdminTargetValidator.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the privilege checker
     * @param targetValidator     UserAdminTargetValidator target-provider and site-assignment validator
     */
    public ProviderUpdate2Action(SecurityInfoManager securityInfoManager,
                                 UserAdminTargetValidator targetValidator) {
        this.securityInfoManager = securityInfoManager;
        this.targetValidator = targetValidator;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        String providerNo = request.getParameter("provider_no");
        if (!targetValidator.mayAdministerProvider(loggedInInfo, providerNo)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        if (IsPropertiesOn.isMultisitesEnable() && targetValidator.isSiteScoped(loggedInInfo)) {
            String[] sites = request.getParameterValues("sites");
            if (sites != null) {
                List<Integer> siteIds = new ArrayList<>(sites.length);
                for (String rawSiteId : sites) {
                    try {
                        siteIds.add(Integer.valueOf(rawSiteId.trim()));
                    } catch (NumberFormatException e) {
                        response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid site identifier");
                        return NONE;
                    }
                }
                if (!targetValidator.mayAssignSites(loggedInInfo, siteIds)) {
                    throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                }
            }
        }

        // Only an update that passed every check above tells ONE ID the provider is changing.
        if (providerNo != null && !providerNo.isBlank()
                && new io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability().isOntarioBillingRegion()
                && SpringUtils.getBeanFactory() != null
                && SpringUtils.getBeanFactory().containsBean("oneIdLifecycleInvalidationService")) {
            io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService oneIdLifecycle =
                    SpringUtils.getBean(
                            io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService.class);
            if (oneIdLifecycle != null) {
                oneIdLifecycle.onProviderOrRoleChanged(
                        providerNo,
                        loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null,
                        request.getRemoteAddr());
            }
        }

        return SUCCESS;
    }
}
