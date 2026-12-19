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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Security gate for the Admin Save My Group page.
 *
 * <p>Requires {@code _admin.schedule.groupCreate} write privilege and POST.
 * Under multisite with {@code _site_access_privacy}, enforces through
 * {@link UserAdminTargetValidator} that every selected provider shares an active site
 * with the acting administrator.</p>
 *
 * @since 2026-04-05
 */
public class AdminSaveMyGroup2Action extends ActionSupport {

    private final transient SecurityInfoManager securityInfoManager;
    private final transient UserAdminTargetValidator targetValidator;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public AdminSaveMyGroup2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(UserAdminTargetValidator.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the privilege checker
     * @param targetValidator     UserAdminTargetValidator multisite site-scope validator
     */
    public AdminSaveMyGroup2Action(SecurityInfoManager securityInfoManager,
                                   UserAdminTargetValidator targetValidator) {
        this.securityInfoManager = securityInfoManager;
        this.targetValidator = targetValidator;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.schedule.groupCreate", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.schedule.groupCreate)");
        }

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        if (targetValidator.isSiteScoped(loggedInInfo)) {
            String[] nums = request.getParameterValues("data");
            if (nums != null) {
                for (String datano : nums) {
                    String targetProviderNo = request.getParameter("provider_no" + datano);
                    if (!targetValidator.sharesActiveSiteWith(loggedInInfo, targetProviderNo)) {
                        throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                    }
                }
            }
        }

        return SUCCESS;
    }
}
