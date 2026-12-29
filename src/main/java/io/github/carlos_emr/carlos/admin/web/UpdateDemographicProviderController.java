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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Security gate for the Update Demographic Provider admin page.
 *
 * <p>Requires {@code _admin.misc} read privilege before forwarding to the JSP.
 * POST mutations additionally require write privilege and run in a scoped transaction.</p>
 *
 * @since 2026-04-05
 */
@PageController
public class UpdateDemographicProviderController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    private final transient io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService reassignments;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public UpdateDemographicProviderController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     * @param reassignments DemographicProviderReassignmentService the injected collaborator
     */
    public UpdateDemographicProviderController(SecurityInfoManager securityInfoManager,
            io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService reassignments) {
        this.securityInfoManager = securityInfoManager;
        this.reassignments = reassignments;
    }

    @RequestMapping(path = "/admin/UpdateDemographicProvider", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/updatedemographicprovider.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "r", null)) {
            throw new SecurityException("missing required sec object (_admin.misc)");
        }

        String operation = request.getParameter("update");
        if (operation != null) {
            var response = CurrentRequest.getResponse();
            if (!"POST".equals(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
                return NONE;
            }
            // The blocking CSRFGuard filter validates all POSTs to this route.
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "w", null)) {
                throw new SecurityException("missing required sec object (_admin.misc w)");
            }
            String suffix = switch (operation) {
                case "UpdateResident" -> "2";
                case "UpdateNurse" -> "1";
                case "UpdateMidwife" -> "4";
                case "UpdateMrp" -> "5";
                default -> null;
            };
            if (suffix == null) {
                response.sendError(400, "Unknown reassignment operation");
                return NONE;
            }
            try {
                int count = reassignments.reassign(loggedInInfo, operation,
                        request.getParameter("oldcust" + suffix), request.getParameter("newcust" + suffix),
                        request.getParameter("last_name_from"), request.getParameter("last_name_to"));
                request.setAttribute("reassignedProviderCount", count);
            } catch (IllegalArgumentException invalid) {
                response.sendError(400, "Invalid provider or name range");
                return NONE;
            }
        }
        return SUCCESS;
    }
}
