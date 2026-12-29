/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.gate;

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
 * Gate of the "Create new patient" route ({@code demographic/ViewDemographicAddARecordHtm}), which
 * replaced the old {@code demographicaddarecordhtm.jsp}. Enforces {@code _demographic} {@code w}
 * privilege, then chains to {@code demographic/DemographicAdd} inside the same request, so the
 * appointment being booked and the search terms that the patient search pages POST reach the add
 * form (#6918; a redirect carried only a query string, and those pages send none). Part of the
 * demographic module security-hardening migration (2Action gate pattern from #1109, #1629, #1632,
 * #1644, #1662, #1663, #1665, #1666, #1667).
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewDemographicAddARecordHtmController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    public ViewDemographicAddARecordHtmController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/demographic/ViewDemographicAddARecordHtm",
            method = {RequestMethod.GET, RequestMethod.POST})
    // Not a redirect: "Create new patient" on the search pages posts the appointment being booked and the
    // search terms (#6918).
    @Outcome(forward = "/demographic/DemographicAdd")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        return SUCCESS;
    }
}
