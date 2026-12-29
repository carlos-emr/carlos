/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.admin.web;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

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
@PageController
public class ProviderUpdateController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;
    private final transient UserAdminTargetValidator targetValidator;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ProviderUpdateController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(UserAdminTargetValidator.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the privilege checker
     * @param targetValidator     UserAdminTargetValidator target-provider and site-assignment validator
     */
    public ProviderUpdateController(SecurityInfoManager securityInfoManager,
                                 UserAdminTargetValidator targetValidator) {
        this.securityInfoManager = securityInfoManager;
        this.targetValidator = targetValidator;
    }

    @RequestMapping(path = "/admin/ProviderUpdate", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "phoneError", view = "/WEB-INF/jsp/common/phoneFormError.jsp")
    @Outcome(view = "/WEB-INF/jsp/admin/providerupdate.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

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

        String refusal = ProviderRecordPhoneForm.check(request, false).refusal(request, response);
        if (refusal != null) {
            return refusal;
        }
        // The interceptor runs after providerupdate.jsp has written the accepted change.
        OneIdProviderChangeInterceptor.schedule(request, loggedInInfo, providerNo);
        return SUCCESS;
    }
}
