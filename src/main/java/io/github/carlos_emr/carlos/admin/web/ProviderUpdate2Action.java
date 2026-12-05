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

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Security gate for the Provider Update admin page.
 *
 * <p>Requires either {@code _admin} or {@code _admin.userAdmin} read privilege.
 * POST method is enforced; non-POST requests receive HTTP 405.
 * All provider update logic is handled by the JSP.</p>
 *
 * @since 2026-04-05
 */
public class ProviderUpdate2Action extends ActionSupport {

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        String targetProviderNo = request.getParameter("provider_no");
        if (targetProviderNo != null && !targetProviderNo.isBlank()
                && new io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability().isOntarioBillingRegion()
                && SpringUtils.getBeanFactory() != null
                && SpringUtils.getBeanFactory().containsBean("oneIdLifecycleInvalidationService")) {
            io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService oneIdLifecycle =
                    SpringUtils.getBean(
                            io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService.class);
            if (oneIdLifecycle != null) {
                oneIdLifecycle.onProviderOrRoleChanged(
                        targetProviderNo,
                        loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null,
                        request.getRemoteAddr());
            }
        }

        return SUCCESS;
    }
}
