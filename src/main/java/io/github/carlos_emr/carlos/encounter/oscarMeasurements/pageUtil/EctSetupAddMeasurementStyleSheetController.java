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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Setup action that renders the Add Measurement Style Sheet upload form.
 * Separates form rendering from form submission processing handled by
 * {@link EctAddMeasurementStyleSheetController}.
 *
 * @since 2026-04-04
 */
@PageController
public final class EctSetupAddMeasurementStyleSheetController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public EctSetupAddMeasurementStyleSheetController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Verifies the logged-in user has admin or measurement admin read privileges,
     * then forwards to the stylesheet upload form JSP.
     *
     * @return String {@code "continue"} on successful authorization
     * @throws SecurityException if the user lacks {@code _admin} or {@code _admin.measurements} read privilege
     */
    @RequestMapping(path = "/encounter/oscarMeasurements/SetupAddMeasurementStyleSheet",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "continue", view = "/WEB-INF/jsp/encounter/oscarMeasurements/AddMeasurementStyleSheet.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.measurements", "r", null)) {
            throw new SecurityException("missing required security object (_admin or _admin.measurements)");
        }

        return "continue";
    }
}
