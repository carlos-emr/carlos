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
package io.github.carlos_emr.carlos.schedule.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Gate action for the bulk schedule date creation page (schedulecreatedate.jsp).
 * Enforces schedule admin write privilege before forwarding to the JSP.
 * Bulk operations (bFirstDisp absent or "1") require POST to prevent CSRF on write operations.
 *
 * @since 2026-04-05
 */
@PageController
public final class ScheduleCreateDateController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    public ScheduleCreateDateController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Validates schedule admin write privilege and enforces POST-only access for bulk date generation.
     *
     * @return String {@link #SUCCESS} when access is allowed, {@link #NONE} when a mutation arrived via non-POST
     * @throws SecurityException when the required privilege is missing
     * @throws Exception if writing the 405 response fails
     * @since 2026-04-05
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @GetOrPostMapping("/schedule/CreateDate")
    @RequiresPrivilege(value = "_admin.schedule", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/schedule/schedulecreatedate.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // Bulk date generation (bFirstDisp absent or "1") writes to DB — require POST.
        // Month-navigation reloads (bFirstDisp="0") are GET-only display operations.
        String bFirstDisp = request.getParameter("bFirstDisp");
        boolean isMutation = bFirstDisp == null || "1".equals(bFirstDisp);
        if (isMutation && !"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        ScheduleSiteAccessValidator.requireProviderAccess(
                securityInfoManager, loggedInInfo, request.getParameter("provider_no"), false);

        return SUCCESS;
    }
}
