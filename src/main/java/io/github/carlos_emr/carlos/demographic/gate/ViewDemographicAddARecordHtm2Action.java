/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.gate;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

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
public final class ViewDemographicAddARecordHtm2Action extends ActionSupport {

    private final transient SecurityInfoManager securityInfoManager;

    public ViewDemographicAddARecordHtm2Action(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    public ViewDemographicAddARecordHtm2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.requireLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        return SUCCESS;
    }
}
