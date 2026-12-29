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

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.PostMapping;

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
@PageController
public class AdminSaveMyGroupController extends PageSupport {

    private final transient UserAdminTargetValidator targetValidator;

    /**
     * Creates the controller with its collaborators.
     *
     * @param targetValidator     UserAdminTargetValidator multisite site-scope validator
     */
    public AdminSaveMyGroupController(UserAdminTargetValidator targetValidator) {
        this.targetValidator = targetValidator;
    }

    @PostMapping("/admin/AdminSaveMyGroup")
    @RequiresPrivilege(value = "_admin.schedule.groupCreate", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/admin/adminsavemygroup.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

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
