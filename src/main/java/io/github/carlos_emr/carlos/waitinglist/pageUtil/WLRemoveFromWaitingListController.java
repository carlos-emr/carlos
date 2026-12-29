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
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.waitinglist.util.WLWaitingListUtil;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * POST-only endpoint that removes a patient from a waiting list and renders a
 * small close-the-popup HTML page. Replaces the scriptlet-driven
 * {@code waitinglist/RemoveFromWaitingList.jsp} which ran
 * {@code removeFromWaitingList} against any GET request without privilege or
 * HTTP-method enforcement.
 */
@PageController
public final class WLRemoveFromWaitingListController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final WaitingListAvailabilityService waitingListAvailabilityService;

    public WLRemoveFromWaitingListController(SecurityInfoManager securityInfoManager,
            WaitingListAvailabilityService waitingListAvailabilityService) {
        this.securityInfoManager = securityInfoManager;
        this.waitingListAvailabilityService = waitingListAvailabilityService;
    }

    @PostMapping("/waitinglist/RemoveFromWaitingList")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/waitinglist/removeFromWaitingListResult.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String waitingListId = normalizePositiveId(request.getParameter("listId"));
        String demographicNo = normalizePositiveId(request.getParameter("demographicNo"));

        if (waitingListId == null || demographicNo == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        if (ReportCohortAccessResolver.withSecurityManager(securityInfoManager)
                .filterAllowedDemographics(loggedInInfo, java.util.List.of(Integer.valueOf(demographicNo)),
                        "_demographic", SecurityInfoManager.WRITE).isEmpty()) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        // Any list the patient page shows may be left, including another group's or a retired
        // one; only adding is limited to the provider's own current lists.
        if (!waitingListAvailabilityService
                .removeIfListExists(Integer.parseInt(waitingListId),
                        () -> WLWaitingListUtil.removeFromWaitingList(waitingListId, demographicNo))) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        return SUCCESS;
    }

    private static String normalizePositiveId(String rawValue) {
        if (rawValue == null) {
            return null;
        }

        String trimmedValue = rawValue.trim();
        if (trimmedValue.isEmpty()) {
            return null;
        }

        try {
            int parsedValue = Integer.parseInt(trimmedValue);
            return parsedValue > 0 ? Integer.toString(parsedValue) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
