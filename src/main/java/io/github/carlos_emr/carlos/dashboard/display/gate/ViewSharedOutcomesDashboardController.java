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
package io.github.carlos_emr.carlos.dashboard.display.gate;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

import org.springframework.web.bind.annotation.GetMapping;

/**
 * View gate for {@code web/dashboard/display/sharedOutcomesDashboard.jsp} —
 * the shared-outcomes dashboard launcher. Requires {@code _dashboardDisplay r},
 * matching {@code DisplayDashboardController}. GET/HEAD only.
 *
 * @since 2026-04-14
 */
@PageController
public final class ViewSharedOutcomesDashboardController extends PageSupport {

    /**
     * Validates authorization then forwards to the shared-outcomes dashboard JSP.
     *
     * @return {@link #SUCCESS} when authorized and the HTTP method is GET/HEAD;
     *         {@link #NONE} after sending 405 for unsupported methods
     * @throws SecurityException when the session is missing or the caller lacks
     *         {@code _dashboardDisplay r}
     * @throws Exception propagated from Struts I/O
     */
    @GetMapping("/web/dashboard/display/sharedOutcomesDashboard")
    @RequiresPrivilege("_dashboardDisplay")
    @Outcome(view = "/WEB-INF/jsp/web/dashboard/display/sharedOutcomesDashboard.jsp")
    public String execute() throws Exception {
        return SUCCESS;
    }
}
