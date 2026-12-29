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
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.DemographicExtensionScript;

/**
 * View gate for {@code demographic/demographiceditdemographic.js.jsp}. Enforces {@code _demographic}
 * {@code r} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/demographic/} location. Part of the demographic
 * module security-hardening migration (2Action gate pattern from #1109,
 * #1629, #1632, #1644, #1662, #1663, #1665, #1666, #1667).
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewDemographicEditDemographicJsController extends PageSupport {

    @GetOrPostMapping("/demographic/ViewDemographicEditDemographicJs")
    @RequiresPrivilege("_demographic")
    @Outcome(view = "/WEB-INF/jsp/demographic/demographiceditdemographic.js.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        boolean extension = "extension".equals(request.getParameter("asset"));

        if (extension) {
            response.setContentType("application/javascript; charset=UTF-8");
            response.setHeader("Cache-Control", "private, no-store");
            response.getOutputStream().write(DemographicExtensionScript.from(CarlosProperties.getInstance()).bytes());
            return NONE;
        }
        return SUCCESS;
    }
}
